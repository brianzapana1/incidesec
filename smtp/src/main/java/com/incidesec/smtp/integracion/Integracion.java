package com.incidesec.smtp.integracion;

import com.incidesec.smtp.analisis.ExtractorContenido;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.IdCola;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.integracion.ClienteIncideSec.Ambito;
import com.incidesec.smtp.integracion.ClienteIncideSec.Respuesta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

/**
 * Integración con IncideSec (F5): un solo hilo recorre, por turnos, los canales de órdenes, contenido bajo demanda,
 * políticas e ingesta de eventos (y la entrega local de F6 si está configurada). La recepción SMTP nunca espera a
 * este hilo: si IncideSec no responde, el correo se sigue aceptando con la última política válida y los eventos esperan
 * en el outbox. Cada canal tiene su propio reintento con espera exponencial (backoff) y respeta {@code Retry-After}.
 * Un solo hilo evita carreras entre una orden RETENER y la entrega del mismo mensaje.
 * La consistencia no depende del apagado: todo lo que hace este hilo es durable y se reconcilia al arrancar.
 */
public final class Integracion implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Integracion.class.getName());
    static final long ESPERA_MAXIMA_MS = 300_000;

    /** Paso local opcional que se ejecuta en cada vuelta (F6: entrega a buzones). */
    @FunctionalInterface
    public interface Paso {
        void ejecutar() throws IOException;
    }

    enum Canal {
        ORDENES, VEREDICTOS, CONTENIDO, POLITICAS, INGESTA, EVALUACION, ENTREGA
    }

    private final ClienteIncideSec cliente;
    private final ColaDurable cola;
    private final Outbox outbox;
    private final PoliticasRemotas politicas;
    private final Ordenes ordenes;
    private final Paso entrega;
    private final Evaluaciones evaluaciones;
    private final long intervaloMs;
    private final Map<Canal, Integer> fallos = new EnumMap<>(Canal.class);
    private final Map<Canal, Long> proximo = new EnumMap<>(Canal.class);
    private volatile boolean activa = true;
    static final java.time.Duration ALERTA_SIN_VEREDICTO = java.time.Duration.ofMinutes(60);
    private long ultimaAlertaMs; // 0 = aún no alertó
    private Thread hilo;

    public Integracion(ClienteIncideSec cliente, ColaDurable cola, Outbox outbox, PoliticasRemotas politicas, Ordenes ordenes,
                       Paso entrega, long intervaloMs) {
        this(cliente, cola, outbox, politicas, ordenes, entrega, null, intervaloMs);
    }

    /** F8: con {@code evaluaciones} no nulo, la entrada se envía a IncideSec y se aplican sus veredictos. */
    public Integracion(ClienteIncideSec cliente, ColaDurable cola, Outbox outbox, PoliticasRemotas politicas, Ordenes ordenes,
                       Paso entrega, Evaluaciones evaluaciones, long intervaloMs) {
        this.evaluaciones = evaluaciones;
        this.cliente = cliente;
        this.cola = cola;
        this.outbox = outbox;
        this.politicas = politicas;
        this.ordenes = ordenes;
        this.entrega = entrega;
        this.intervaloMs = intervaloMs;
    }

    public synchronized void iniciar() {
        hilo = Thread.ofPlatform().name("smtp-integracion").daemon(true).start(() -> {
            while (activa) {
                ciclo();
                try {
                    Thread.sleep(intervaloMs);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }

    /** Una vuelta por todos los canales que toca atender ahora. Nunca lanza. */
    public void ciclo() {
        // Orden: primero lo que cambia el estado (órdenes), luego la entrega y por último los eventos que la reflejan.
        if (cliente != null && cliente.tiene(Ambito.ORDENES)) {
            canal(Canal.ORDENES, this::ordenes);
            if (evaluaciones != null) {
                canal(Canal.VEREDICTOS, this::veredictos); // antes de la entrega: un veredicto cambia el estado
            }
            canal(Canal.CONTENIDO, this::contenido);
        }
        if (cliente != null && cliente.tiene(Ambito.POLITICAS) && politicas != null) {
            canal(Canal.POLITICAS, this::politicas);
        }
        if (entrega != null) {
            canal(Canal.ENTREGA, () -> {
                entrega.ejecutar();
                return null;
            });
        }
        if (cliente != null && cliente.tiene(Ambito.INGESTA)) {
            canal(Canal.INGESTA, this::ingesta);
            if (evaluaciones != null) {
                canal(Canal.EVALUACION, this::evaluacion); // después del FILTRADO: el backend decide cuando ya hay señal
            }
        }
    }

    @FunctionalInterface
    private interface Tarea {
        /** @return segundos de Retry-After si el servidor los pidió; {@code null} si fue bien */
        Long ejecutar() throws IOException, InterruptedException, Fallo;
    }

    /** Respuesta HTTP que obliga a esperar (no es un error de transporte). */
    static final class Fallo extends Exception {
        private static final long serialVersionUID = 1L;
        final Long reintentarTras;

        Fallo(String motivo, Long reintentarTras) {
            super(motivo);
            this.reintentarTras = reintentarTras;
        }
    }

    private void canal(Canal c, Tarea t) {
        long ahora = System.currentTimeMillis();
        if (proximo.getOrDefault(c, 0L) > ahora) {
            return;
        }
        try {
            t.ejecutar();
            fallos.remove(c);
            proximo.remove(c);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            activa = false;
        } catch (Fallo | IOException | RuntimeException e) {
            int n = fallos.merge(c, 1, Integer::sum);
            long espera = Math.min(ESPERA_MAXIMA_MS, intervaloMs * (1L << Math.min(n, 16)));
            espera = espera / 2 + ThreadLocalRandom.current().nextLong(espera / 2 + 1); // dispersión: evita sincronizar reintentos
            if (e instanceof Fallo f && f.reintentarTras != null) {
                espera = Math.max(espera, Math.min(ESPERA_MAXIMA_MS, f.reintentarTras * 1000));
            }
            proximo.put(c, ahora + espera);
            // Solo la clase y el motivo: nunca la clave, el cuerpo ni direcciones.
            LOG.warning("integracion: canal " + c + " fallo (" + e.getClass().getSimpleName()
                    + (e instanceof Fallo ? " " + e.getMessage() : "") + "); reintento en " + espera / 1000 + " s");
        }
    }

    private static Fallo fallo(Respuesta r) {
        return new Fallo("HTTP_" + r.estado(), r.reintentarTrasSegundos().orElse(null));
    }

    // ------------------------------------------------------------------ canales

    private Long ordenes() throws IOException, InterruptedException, Fallo {
        Respuesta r = cliente.get("/ordenes", Ambito.ORDENES);
        if (!r.exito()) {
            throw fallo(r);
        }
        for (Object x : Json.lista(Json.objeto(r.cuerpo(), "ordenes").getOrDefault("ordenes", List.of()), "ordenes")) {
            if (!(x instanceof Map<?, ?>)) {
                continue;
            }
            Optional<Ordenes.Resultado> res = ordenes.tratar(Json.objeto(x, "orden"));
            if (res.isEmpty()) {
                continue;
            }
            String id = (String) Json.objeto(x, "orden").get("id");
            Respuesta c = cliente.post("/ordenes/" + id + "/resultado", res.get().comoJson(), Ambito.ORDENES);
            if (c.estado() == 409) {
                LOG.warning("orden " + id + ": IncideSec ya la tiene cerrada (409); no se repite");
            } else if (!c.exito()) {
                throw fallo(c); // se reconfirma en la vuelta siguiente sin volver a ejecutar
            }
        }
        return null;
    }

    private Long veredictos() throws IOException, InterruptedException, Fallo {
        Respuesta r = cliente.get("/ordenes/veredictos", Ambito.ORDENES);
        if (!r.exito()) {
            throw fallo(r);
        }
        for (Object x : Json.lista(Json.objeto(r.cuerpo(), "veredictos").getOrDefault("veredictos", List.of()), "veredictos")) {
            if (!(x instanceof Map<?, ?>)) {
                continue;
            }
            Map<String, Object> v = Json.objeto(x, "veredicto");
            Optional<Evaluaciones.Resultado> res;
            try {
                res = evaluaciones.aplicar(v);
            } catch (IOException e) {
                // H-F8-05: un veredicto que no se puede aplicar no frena a los demás; se reintenta en la vuelta siguiente.
                LOG.severe("veredicto " + v.get("id") + ": no se pudo aplicar (" + e.getClass().getSimpleName() + "); se reintenta");
                continue;
            }
            if (res.isEmpty()) {
                continue;
            }
            Respuesta c = cliente.post("/ordenes/veredictos/" + v.get("id") + "/resultado", res.get().comoJson(), Ambito.ORDENES);
            if (c.estado() == 409) {
                LOG.warning("veredicto " + v.get("id") + ": IncideSec ya lo tiene cerrado (409); no se repite");
            } else if (!c.exito()) {
                throw fallo(c); // se reconfirma en la vuelta siguiente sin volver a aplicar
            }
        }
        return null;
    }

    private Long evaluacion() throws IOException, InterruptedException, Fallo {
        // H-F8-01: alerta (no cambia el estado) si hay mensajes sin veredicto desde hace más de 60 min; como mucho una vez cada 10 min.
        // shortcut: umbral fijo en 60 min, pasarlo a opción si hace falta.
        if (System.currentTimeMillis() - ultimaAlertaMs > 600_000L) {
            long viejos = evaluaciones.sinVeredictoDesde(java.time.Instant.now(), ALERTA_SIN_VEREDICTO);
            if (viejos > 0) {
                ultimaAlertaMs = System.currentTimeMillis();
                LOG.severe("evaluacion: " + viejos + " mensaje(s) sin veredicto desde hace mas de " + ALERTA_SIN_VEREDICTO.toMinutes()
                        + " min; siguen en PENDIENTE_EVALUACION (no se entregan ni se borran). Revise el backend y la IA; si el veredicto es INCIERTO, una persona autorizada puede liberarlo desde Correo retenido.");
            }
        }
        int enviados = 0;
        // H-F8-02: el tope cuenta envíos, no ids; así los mensajes sin entrada válida no acaparan la ventana de 20.
        for (String id : evaluaciones.pendientesDeEnvio(Integer.MAX_VALUE)) {
            if (enviados >= 20) {
                break;
            }
            Optional<Map<String, Object>> e = evaluaciones.entrada(id);
            if (e.isEmpty()) {
                continue; // sin original íntegro no se evalúa; el mensaje sigue sin entregarse
            }
            enviados++;
            Respuesta r = cliente.post("/evaluaciones", e.get(), Ambito.INGESTA);
            if (r.exito()) {
                evaluaciones.enviada(id, "REGISTRADA");
            } else if (r.estado() == 409 || r.estado() == 400) {
                // No cambiará al reintentar; el mensaje queda en PENDIENTE_EVALUACION (sin entrega) y se revisa a mano.
                LOG.severe("evaluacion " + id + ": IncideSec la rechazo (HTTP_" + r.estado() + "); queda sin entregar");
                evaluaciones.enviada(id, "HTTP_" + r.estado());
            } else {
                throw fallo(r);
            }
        }
        return null;
    }

    private Long contenido() throws IOException, InterruptedException, Fallo {
        Respuesta r = cliente.get("/ordenes/contenido", Ambito.ORDENES);
        if (!r.exito()) {
            throw fallo(r);
        }
        for (Object x : Json.lista(Json.objeto(r.cuerpo(), "contenido").getOrDefault("solicitudes", List.of()), "solicitudes")) {
            if (!(x instanceof Map<?, ?>)) {
                continue;
            }
            Map<String, Object> s = Json.objeto(x, "solicitud");
            if (!(s.get("id") instanceof String id) || !Ordenes.UUID.matcher(id).matches()) {
                continue;
            }
            Respuesta c = cliente.post("/ordenes/contenido/" + id, contenidoDe(s), Ambito.ORDENES);
            if (!c.exito() && c.estado() != 409 && c.estado() != 404) {
                throw fallo(c); // 404/409: la solicitud caducó o ya se cerró
            }
        }
        return null;
    }

    /** Respuesta a una solicitud de contenido: solo un mensaje de ESTA cola cuyo destinatario coincida. */
    public Map<String, Object> contenidoDe(Map<String, Object> s) throws IOException {
        Map<String, Object> r = new LinkedHashMap<>();
        String q = s.get("smtpQueueId") instanceof String v ? v : "";
        Optional<Metadatos> md = IdCola.valido(q) ? cola.leer(q) : Optional.empty();
        String dest = s.get("destinatario") instanceof String v ? v.toLowerCase(Locale.ROOT) : "";
        String error = null;
        if (md.isEmpty()) {
            error = "COLA_NO_ENCONTRADA";
        } else if (!dest.isEmpty() && md.get().destinatarios().stream().noneMatch(d -> d.toLowerCase(Locale.ROOT).equals(dest))) {
            error = "MENSAJE_DISTINTO";
        }
        Path p = error == null ? cola.contenido(q) : null;
        if (p != null && (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.size(p) != md.get().octetos())) {
            error = "CONTENIDO_NO_DISPONIBLE";
        }
        if (error != null) {
            r.put("estado", "ERROR");
            r.put("codigo", error);
            return r;
        }
        byte[] datos = Files.readAllBytes(p);
        if (!sha256(datos).equals(md.get().sha256())) {
            r.put("estado", "ERROR");
            r.put("codigo", "INTEGRIDAD_FALLIDA"); // el original no coincide con su huella: no se muestra
            return r;
        }
        ExtractorContenido.Contenido c = ExtractorContenido.extraer(datos);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cabeceras", c.cabeceras());
        m.put("texto", c.texto());
        m.put("html", c.html());
        m.put("urls", c.urls());
        List<Map<String, Object>> adj = new ArrayList<>();
        for (ExtractorContenido.Adjunto a : c.adjuntos()) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("nombre", a.nombre());
            x.put("tipo", a.tipo());
            x.put("tamano", a.tamano());
            adj.add(x);
        }
        m.put("adjuntos", adj);
        m.put("truncado", c.truncado());
        r.put("estado", "LISTO");
        r.put("codigo", "LISTO");
        r.put("contenido", m);
        return r;
    }

    private Long politicas() throws IOException, InterruptedException, Fallo {
        boolean inicial = !politicas.sincronizada();
        if (inicial) { // cache vacia: IncideSec vuelve a enviar lo que este gateway tuvo confirmado antes de aceptar correo
            Respuesta s = cliente.post("/politicas/resincronizar", Map.of(), Ambito.POLITICAS);
            if (!s.exito() && s.estado() != 404) { // 404 = backend anterior sin este endpoint: no hay nada que reaplicar
                throw fallo(s);
            }
        }
        Respuesta r = cliente.get("/politicas", Ambito.POLITICAS);
        if (!r.exito()) {
            throw fallo(r);
        }
        for (Object x : Json.lista(Json.objeto(r.cuerpo(), "politicas").getOrDefault("despliegues", List.of()), "despliegues")) {
            if (!(x instanceof Map<?, ?>)) {
                continue;
            }
            Map<String, Object> d = Json.objeto(x, "despliegue");
            PoliticasRemotas.Resultado res;
            try {
                res = politicas.tratar(d);
            } catch (IOException e) {
                LOG.warning("politicas: despliegue sin id valido; se ignora");
                continue;
            }
            Respuesta c = cliente.post("/politicas/" + d.get("id") + "/resultado", res.comoJson(), Ambito.POLITICAS);
            if (c.estado() == 409) {
                LOG.warning("politicas: despliegue " + d.get("id") + " ya cerrado en IncideSec (409)");
            } else if (!c.exito()) {
                throw fallo(c);
            } else if (c.cuerpo() instanceof Map<?, ?> b && "CONFIRMADO".equals(res.estado()) && !"CONFIRMADO".equals(b.get("estado"))) {
                // NUEVO-11: el backend registró otro resultado (p. ej. HASH_DISTINTO) aunque respondió 200.
                LOG.severe("politicas: IncideSec no registro como CONFIRMADO el despliegue " + d.get("id") + "; revisar");
            }
        }
        if (inicial) {
            politicas.marcarSincronizada(); // todo lo confirmado antes quedo reaplicado: desde aqui se acepta correo con la politica completa
        }
        return null;
    }

    private Long ingesta() throws IOException, InterruptedException, Fallo {
        List<Outbox.Pendiente> pendientes = outbox.pendientes(100);
        if (pendientes.isEmpty()) {
            return null;
        }
        enviarLote(pendientes, true);
        return null;
    }

    private void enviarLote(List<Outbox.Pendiente> unidades, boolean partirSiFalla) throws IOException, InterruptedException, Fallo {
        List<Map<String, Object>> eventos = new ArrayList<>();
        List<Integer> unidadDe = new ArrayList<>();
        StringBuilder claves = new StringBuilder();
        for (int u = 0; u < unidades.size(); u++) {
            for (Map<String, Object> e : unidades.get(u).eventos()) {
                eventos.add(e);
                unidadDe.add(u);
            }
            claves.append(unidades.get(u).marcador()).append('\n');
        }
        Map<String, Object> lote = new LinkedHashMap<>();
        // Misma composición = misma clave: un reintento del mismo lote devuelve el resultado ya guardado.
        lote.put("idempotenciaClave", "isc-" + sha256(claves.toString().getBytes(StandardCharsets.US_ASCII)).substring(0, 40));
        lote.put("eventos", eventos);
        Respuesta r = cliente.post("", lote, Ambito.INGESTA);
        if ((r.estado() == 400 || r.estado() == 413) && partirSiFalla && unidades.size() > 1) {
            for (Outbox.Pendiente p : unidades) { // aísla la unidad que el backend no acepta
                enviarLote(List.of(p), false);
            }
            return;
        }
        if (r.estado() == 400 && unidades.size() == 1) {
            outbox.descartar(unidades.get(0), "HTTP_400");
            return;
        }
        if (!r.exito()) {
            throw fallo(r);
        }
        boolean[] rechazada = new boolean[unidades.size()];
        String[] motivo = new String[unidades.size()];
        Object resultados = Json.objeto(r.cuerpo(), "ingesta").get("resultados");
        for (Object x : resultados instanceof List<?> l ? l : List.of()) {
            Map<String, Object> res = Json.objeto(x, "resultado");
            if (res.get("indice") instanceof java.math.BigDecimal i && i.intValue() >= 0 && i.intValue() < eventos.size()
                    && "RECHAZADA".equals(res.get("resultado"))) {
                int u = unidadDe.get(i.intValue());
                rechazada[u] = true;
                motivo[u] = res.get("motivo") instanceof String m ? m : "RECHAZADA";
            }
        }
        for (int u = 0; u < unidades.size(); u++) {
            if (rechazada[u]) {
                outbox.descartar(unidades.get(u), motivo[u]); // no cambiará al reintentar (validación o conflicto)
            } else {
                outbox.confirmar(unidades.get(u)); // REGISTRADA o DUPLICADA
            }
        }
        LOG.info("integracion: lote de " + eventos.size() + " eventos enviado");
    }

    static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public synchronized void close() {
        activa = false;
        if (hilo != null) {
            hilo.interrupt();
        }
    }
}
