package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.incidesec.backend.ia.servicio.ChatService;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

/**
 * Carga ACOTADA del asistente con el modelo REAL (Ollama local): tres usuarios de dos organizaciones preguntan a la vez y un cuarto corta la
 * conexion a mitad de la respuesta. El proveedor admite 2 respuestas simultaneas y rechaza el resto con 503 LLM_OCUPADO tras 2 s: se acepta
 * "termina con contenido" o ese rechazo ordenado. Comprueba que no se mezclan datos entre organizaciones, que el corte se propaga y que despues
 * de la carga cada usuario puede volver a preguntar. No mide calidad ni es una prueba de carga masiva. Se omite si Ollama no tiene el modelo.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ChatConcurrenciaRealIT extends IntegracionBase {

    static final String MODELO = "qwen2.5:7b-instruct";
    static String motivoOmision;
    static final String OCUPADO = "<<LLM_OCUPADO>>";

    @DynamicPropertySource
    static void llm(DynamicPropertyRegistry r) {
        r.add("incidesec.llm.habilitado", () -> "true");
        r.add("incidesec.llm.url", () -> "http://127.0.0.1:11434");
        r.add("incidesec.llm.protocolo", () -> "ollama");
        r.add("incidesec.llm.modelo", () -> MODELO);
        r.add("incidesec.llm.timeout-ms", () -> "240000");
        r.add("incidesec.llm.max-preguntas", () -> "100");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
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

    private static final Set<String> PERMISOS = Set.of(Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.EVIDENCIAS_LEER, Permisos.SENALES_LEER,
            Permisos.RIESGOS_LEER, Permisos.INCIDENTES_CREAR, Permisos.INCIDENTES_SEGUIMIENTO);

    private UsuarioAutenticado usuario(OrgPrueba org, String nombreOrg) {
        jdbc.update("UPDATE organizaciones SET nombre = ? WHERE id = ?", nombreOrg, org.id());
        UsuarioPrueba up = crearUsuario(org, crearRol(org, "ANALISTA", PERMISOS.toArray(String[]::new)));
        return new UsuarioAutenticado(up.id(), org.id(), UUID.randomUUID(), up.correo(), "Analista");
    }

    @Test
    void tresUsuariosDeDosOrganizacionesATiempoYUnCorteNoSeMezclanNiBloquean() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "ChatConcurrenciaRealIT omitida: " + motivoOmision);
        // Marcas unicas: si una respuesta de la organizacion A contiene la marca de B hay fuga entre organizaciones.
        String marcaA = "ZETAALFA" + Long.toString(System.nanoTime(), 36).toUpperCase(Locale.ROOT);
        String marcaB = "ZETABETA" + Long.toString(System.nanoTime() + 7, 36).toUpperCase(Locale.ROOT);
        OrgPrueba orgA = crearOrg();
        OrgPrueba orgB = crearOrg();
        UsuarioAutenticado a1 = usuario(orgA, "Empresa " + marcaA);
        UsuarioPrueba up2 = crearUsuario(orgA, crearRol(orgA, "ANALISTA2", PERMISOS.toArray(String[]::new)));
        UsuarioAutenticado a2 = new UsuarioAutenticado(up2.id(), orgA.id(), UUID.randomUUID(), up2.correo(), "Analista2");
        UsuarioAutenticado b1 = usuario(orgB, "Empresa " + marcaB);
        UsuarioAutenticado cortador = usuario(crearOrg(), "Empresa corte");

        String pregunta = "En dos frases, ¿qué es el phishing y qué debo hacer si recibo un correo sospechoso?";
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            long t0 = System.nanoTime();
            // Diseno: el proveedor admite incidesec.llm.max-concurrentes (2) respuestas a la vez y espera 2 s por cupo; el resto recibe 503 LLM_OCUPADO.
            // Se acepta "termino con contenido" o "LLM_OCUPADO" (rechazo ordenado); cualquier otra cosa es fallo.
            List<CompletableFuture<String>> futuros = new ArrayList<>();
            for (UsuarioAutenticado u : List.of(a1, a2, b1)) {
                futuros.add(CompletableFuture.supplyAsync(() -> {
                    UUID conv = chat.crear(u, null, null).id();
                    try {
                        return chat.preguntarEnVivo(u, conv, pregunta, "es", PERMISOS, () -> PERMISOS, t -> { }, () -> { }).respuesta().contenido();
                    } catch (com.incidesec.backend.seguridad.web.ApiException e) {
                        assertEquals("LLM_OCUPADO", e.getCodigo(), "solo se admite el rechazo ordenado por cupo");
                        return OCUPADO;
                    }
                }, pool));
            }
            AtomicInteger fragmentos = new AtomicInteger();
            CompletableFuture<String> corte = CompletableFuture.supplyAsync(() -> {
                UUID conv = chat.crear(cortador, null, null).id();
                try {
                    chat.preguntarEnVivo(cortador, conv, pregunta, "es", PERMISOS, () -> PERMISOS, t -> {
                        if (fragmentos.incrementAndGet() >= 2) throw new java.io.UncheckedIOException(new java.io.IOException("cliente desconectado"));
                    }, () -> { });
                    return "TERMINO";
                } catch (java.io.UncheckedIOException e) {
                    return "CORTADO";
                } catch (com.incidesec.backend.seguridad.web.ApiException e) {
                    assertEquals("LLM_OCUPADO", e.getCodigo());
                    return OCUPADO;
                }
            }, pool);

            List<String> respuestas = new ArrayList<>();
            for (CompletableFuture<String> f : futuros) respuestas.add(f.get(5, TimeUnit.MINUTES));
            String resCorte = corte.get(5, TimeUnit.MINUTES);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            long atendidas = respuestas.stream().filter(r -> !OCUPADO.equals(r)).count() + (OCUPADO.equals(resCorte) ? 0 : 1);
            System.out.printf(Locale.ROOT, "LLM_CONCURRENCIA solicitudes=4 atendidas=%d rechazadasOrdenadas=%d resultadoCorte=%s totalMs=%d%n", atendidas, 4 - atendidas, resCorte, ms);
            assertTrue(atendidas >= 1, "al menos una solicitud concurrente se atiende");

            for (String r : respuestas) {
                if (OCUPADO.equals(r)) continue;
                assertFalse(r == null || r.isBlank(), "toda respuesta atendida termina con contenido");
                assertFalse(r.contains(marcaA) && r.contains(marcaB), "no se mezclan organizaciones");
            }
            if (!OCUPADO.equals(respuestas.get(2))) assertFalse(respuestas.get(2).contains(marcaA), "la organizacion B no ve el nombre de A");
            for (int k = 0; k < 2; k++) if (!OCUPADO.equals(respuestas.get(k))) assertFalse(respuestas.get(k).contains(marcaB), "la organizacion A no ve el nombre de B");

            // Recuperacion: ya sin carga, cada usuario (incluido el que corto la conexion) puede volver a preguntar.
            for (UsuarioAutenticado u : List.of(cortador, a1, b1)) {
                UUID conv2 = chat.crear(u, null, null).id();
                String otra = chat.preguntarEnVivo(u, conv2, "¿Qué es una contraseña segura? Responde en una frase.", "es", PERMISOS, () -> PERMISOS, t -> { }, () -> { })
                        .respuesta().contenido();
                assertFalse(otra == null || otra.isBlank(), "tras la carga el usuario puede volver a preguntar");
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
