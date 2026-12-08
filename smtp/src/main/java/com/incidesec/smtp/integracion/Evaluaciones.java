package com.incidesec.smtp.integracion;

import com.incidesec.smtp.analisis.ExtractorContenido;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.IdCola;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * F8: evaluación preentrega obligatoria con las dos IA de IncideSec (contrato v1, doc 22 del módulo SMTP).
 * <ul>
 *   <li>{@link #obligatoria}: todo lo que la política acepta (ENTREGAR, ADVERTIR, RETENER) queda en
 *       {@code PENDIENTE_EVALUACION}, que no se entrega ni se libera. La acción de la política se conserva en
 *       {@code decision.accion} y viaja a IncideSec como un dato más.</li>
 *   <li>{@link #entrada}: la entrada mínima que necesitan las IA (asunto, texto, URLs como texto, adjuntos sin
 *       contenido, autenticación e {@code ISC_*}), solo si el original coincide con su huella.</li>
 *   <li>{@link #aplicar}: el veredicto autenticado de IncideSec, con comparar-y-cambiar desde
 *       {@code PENDIENTE_EVALUACION} y el mismo {@code sha256}. El resultado se guarda en {@code veredictos/<id>} antes
 *       de confirmarlo: si la confirmación se pierde, la vuelta siguiente reconfirma sin repetir.</li>
 * </ul>
 * Después del {@code 250} nunca se rechaza ni se genera un rebote: un bloqueo es una cuarentena ({@code BLOQUEADO}).
 */
public final class Evaluaciones {

    private static final Logger LOG = Logger.getLogger(Evaluaciones.class.getName());
    static final int MAX_TEXTO = 20_000;
    static final int MAX_ASUNTO = 998;
    static final int MAX_URLS = 50;
    static final int MAX_URL = 2048;
    static final int MAX_ADJUNTOS = 50;
    private static final Pattern ETIQUETA = Pattern.compile("<[^>]*>");
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{64}");
    private static final Set<String> ACCIONES = Set.of("ENTREGAR", "ADVERTIR", "RETENER");

    public record Resultado(String estado, String codigo) {
        Map<String, Object> comoJson() {
            return Map.of("estado", estado, "codigo", codigo);
        }
    }

    private final ColaDurable cola;
    private final SistemaArchivos fs;
    private final Path enviadas;
    private final Path veredictos;

    public Evaluaciones(ColaDurable cola) throws IOException {
        this.cola = cola;
        this.fs = cola.sistemaArchivos();
        this.enviadas = directorio(cola.directorio().resolve("evaluaciones"));
        this.veredictos = directorio(cola.directorio().resolve("veredictos"));
    }

    private static Path directorio(Path d) throws IOException {
        if (Files.isSymbolicLink(d)) {
            throw new IOException(d.getFileName() + ": enlace simbolico");
        }
        if (!Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(d);
        }
        if (d.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(d, PosixFilePermissions.fromString("rwx------"));
        }
        return d;
    }

    // ------------------------------------------------------------------ aceptación

    /** Envuelve el clasificador de políticas: lo aceptado queda pendiente de la evaluación de IncideSec. */
    public static ColaDurable.Clasificador obligatoria(ColaDurable.Clasificador base) {
        return new ColaDurable.Clasificador() {
            @Override
            public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre) throws IOException {
                return pendiente(base.clasificar(contenido, sobre));
            }

            @Override
            public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre, String ip) throws IOException {
                return pendiente(base.clasificar(contenido, sobre, ip));
            }
        };
    }

    static ColaDurable.Clasificacion pendiente(ColaDurable.Clasificacion c) {
        // RECHAZAR/DIFERIR (estado null) no se aceptan: siguen igual. ACEPTADO (sin política) no se da con integración.
        return c.estado() == EstadoMensaje.PENDIENTE_ENTREGA || c.estado() == EstadoMensaje.RETENIDO
                ? new ColaDurable.Clasificacion(EstadoMensaje.PENDIENTE_EVALUACION, null, c.atributos()) : c;
    }

    // ------------------------------------------------------------------ envío de la entrada

    /** Mensajes en {@code PENDIENTE_EVALUACION} cuya entrada aún no confirmó IncideSec. */
    public List<String> pendientesDeEnvio(int max) throws IOException {
        List<String> r = new ArrayList<>();
        for (String id : cola.identificadores()) {
            if (r.size() >= max) {
                break;
            }
            if (Files.exists(enviadas.resolve(id), LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            Optional<Metadatos> md;
            try {
                md = cola.leer(id);
            } catch (IOException e) {
                continue; // corrupto: lo aparta la recuperación al arrancar
            }
            if (md.isPresent() && md.get().estado() == EstadoMensaje.PENDIENTE_EVALUACION) {
                r.add(id);
            }
        }
        return r;
    }

    /** H-F8-01: cuántos mensajes llevan más de {@code umbral} en PENDIENTE_EVALUACION. Solo informa: no cambia estado, no entrega ni borra. */
    public long sinVeredictoDesde(Instant ahora, java.time.Duration umbral) throws IOException {
        long n = 0;
        for (String id : cola.identificadores()) {
            Optional<Metadatos> md;
            try {
                md = cola.leer(id);
            } catch (IOException e) {
                continue;
            }
            if (md.isPresent() && md.get().estado() == EstadoMensaje.PENDIENTE_EVALUACION && md.get().recibido().plus(umbral).isBefore(ahora)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Entrada mínima para las IA, o vacía si el original no está o no coincide con su huella (no se evalúa un contenido
     * distinto del aceptado; el mensaje sigue sin entregarse).
     */
    public Optional<Map<String, Object>> entrada(String id) throws IOException {
        Optional<Metadatos> md = cola.leer(id);
        if (md.isEmpty() || md.get().estado() != EstadoMensaje.PENDIENTE_EVALUACION) {
            return Optional.empty();
        }
        Metadatos m = md.get();
        Path p = cola.contenido(id);
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.size(p) != m.octetos()) {
            return Optional.empty();
        }
        byte[] datos = Files.readAllBytes(p);
        if (!Integracion.sha256(datos).equals(m.sha256())) {
            LOG.severe("evaluacion: el original de " + id + " no coincide con su huella; no se evalua ni se entrega");
            return Optional.empty();
        }
        ExtractorContenido.Contenido c = ExtractorContenido.extraer(datos);
        boolean truncado = c.truncado();
        String texto = c.texto() != null && !c.texto().isBlank() ? c.texto()
                : c.html() == null ? "" : ETIQUETA.matcher(c.html()).replaceAll(" ");
        if (texto.length() > MAX_TEXTO) {
            texto = texto.substring(0, MAX_TEXTO);
            truncado = true;
        }
        String asunto = c.cabeceras().getOrDefault("subject", "");
        if (asunto.length() > MAX_ASUNTO) {
            asunto = asunto.substring(0, MAX_ASUNTO);
            truncado = true;
        }
        List<String> urls = new ArrayList<>();
        for (String u : c.urls()) {
            if (urls.size() >= MAX_URLS || u.length() > MAX_URL) {
                truncado = true;
                continue;
            }
            urls.add(u);
        }
        List<Map<String, Object>> adj = new ArrayList<>();
        for (ExtractorContenido.Adjunto a : c.adjuntos()) {
            if (adj.size() >= MAX_ADJUNTOS) {
                truncado = true;
                break;
            }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("nombre", a.nombre() == null ? null : recortar(a.nombre(), 255));
            x.put("tipo", a.tipo() == null ? null : recortar(a.tipo(), 255));
            x.put("tamano", a.tamano());
            adj.add(x);
        }
        Map<String, String> at = m.atributos();
        Map<String, Object> auth = new LinkedHashMap<>();
        for (String k : List.of("spf", "dkim", "dmarc")) {
            String v = at.get("autenticacion." + k);
            if (v != null && v.matches("[A-Z]{2,12}")) {
                auth.put(k, v);
            }
        }
        List<String> indicadores = new ArrayList<>();
        for (String i : at.getOrDefault("analisis.indicadores", "").split(",")) {
            if (i.matches("ISC_[A-Z_]{1,60}") && indicadores.size() < 64) {
                indicadores.add(i);
            }
        }
        String accion = at.getOrDefault("decision.accion", "");
        if (!ACCIONES.contains(accion)) {
            return Optional.empty(); // no debería ocurrir: PENDIENTE_EVALUACION solo nace de esas tres acciones
        }
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("smtpQueueId", id);
        e.put("sha256", m.sha256());
        e.put("remitente", m.remitente().isEmpty() ? "<>" : m.remitente());
        e.put("destinatarios", m.destinatarios());
        e.put("asunto", asunto);
        e.put("texto", texto);
        e.put("urls", urls);
        e.put("adjuntos", adj);
        e.put("autenticacion", auth);
        e.put("indicadores", indicadores);
        e.put("accionPolitica", accion);
        e.put("versionPolitica", at.getOrDefault("decision.politica.origen", "LOCAL") + ":" + at.getOrDefault("decision.politica.version", "0"));
        e.put("truncado", truncado);
        e.put("fechaAceptacion", m.recibido().toString());
        return Optional.of(e);
    }

    private static String recortar(String s, int n) {
        return s.length() > n ? s.substring(0, n) : s;
    }

    /** IncideSec registró la entrada (202, o 200 si ya la tenía): no se vuelve a enviar. */
    public void enviada(String id, String codigo) throws IOException {
        escribirDurable(enviadas, enviadas.resolve(id), codigo.getBytes(StandardCharsets.US_ASCII));
    }

    // ------------------------------------------------------------------ veredictos

    /** @return el resultado a confirmar; vacío si el veredicto no tiene un id válido (no hay a quién informar) */
    public synchronized Optional<Resultado> aplicar(Map<String, Object> v) throws IOException {
        if (!(v.get("id") instanceof String id) || !Ordenes.UUID.matcher(id).matches()) {
            return Optional.empty();
        }
        Path guardado = veredictos.resolve(id);
        if (Files.isRegularFile(guardado, LinkOption.NOFOLLOW_LINKS)) {
            String[] t = Files.readString(guardado, StandardCharsets.US_ASCII).strip().split(" ");
            if (t.length == 2) {
                return Optional.of(new Resultado(t[0], t[1]));
            }
            throw new IOException("resultado de veredicto ilegible");
        }
        Resultado r = resolver(id, v);
        escribirDurable(veredictos, guardado, (r.estado() + " " + r.codigo()).getBytes(StandardCharsets.US_ASCII));
        LOG.info("veredicto " + id + " " + r.estado() + " " + r.codigo());
        return Optional.of(r);
    }

    private Resultado resolver(String id, Map<String, Object> v) throws IOException {
        String q = v.get("smtpQueueId") instanceof String s ? s : "";
        String sha = v.get("sha256") instanceof String s ? s : "";
        String veredicto = v.get("veredicto") instanceof String s ? s : "";
        String categoria = v.get("categoria") instanceof String s ? s : "";
        EstadoMensaje destino = switch (veredicto) {
            case "ENTREGAR" -> categoria.equals("LEGITIMO") ? EstadoMensaje.PENDIENTE_ENTREGA : null;
            // INCIERTO: V14 del backend (retencion concluyente por politica con IA 1 abstenida). La categoria no se falsea y el mensaje queda RETENIDO (liberable por una persona).
            case "RETENER_LIBERABLE" -> categoria.equals("LEGITIMO") || categoria.equals("INCIERTO") ? EstadoMensaje.RETENIDO : null;
            case "RETENER_NO_LIBERABLE" -> categoria.equals("SPAM") ? EstadoMensaje.BLOQUEADO : null;
            case "BLOQUEAR" -> Set.of("PHISHING", "MALWARE_INDICIO").contains(categoria) ? EstadoMensaje.BLOQUEADO : null;
            default -> null;
        };
        // Un veredicto incoherente (p. ej. ENTREGAR un PHISHING) se rechaza aquí también: segunda barrera tras el CHECK de V10.
        if (destino == null || !IdCola.valido(q) || !SHA.matcher(sha).matches()) {
            return fallido("VEREDICTO_INVALIDO");
        }
        Optional<Metadatos> md = cola.leer(q);
        if (md.isEmpty()) {
            return fallido("NO_EN_COLA");
        }
        if (!md.get().sha256().equals(sha)) {
            return fallido("HASH_DISTINTO"); // habla de otro contenido: no se aplica
        }
        if (md.get().estado() != EstadoMensaje.PENDIENTE_EVALUACION) {
            return id.equals(md.get().atributos().get("evaluacion.veredicto.id"))
                    ? new Resultado("APLICADO", "APLICADO") // ya aplicado (caída entre el cambio y el registro)
                    : fallido("ESTADO_NO_EVALUABLE");
        }
        // H-F8-07: la política local que retenía no se anula con un ENTREGAR del backend; queda RETENIDO (liberable por una persona).
        if (destino == EstadoMensaje.PENDIENTE_ENTREGA && "RETENER".equals(md.get().atributos().get("decision.accion"))) {
            LOG.warning("veredicto " + id + ": ENTREGAR sobre una politica RETENER; se retiene (H-F8-07)");
            destino = EstadoMensaje.RETENIDO;
        }
        Map<String, String> cambios = new LinkedHashMap<>();
        cambios.put("evaluacion.veredicto.id", id);
        cambios.put("evaluacion.veredicto", veredicto);
        cambios.put("evaluacion.categoria", categoria);
        if (v.get("versionMotor") instanceof String vm && vm.matches("[A-Za-z0-9._-]{1,40}")) {
            cambios.put("evaluacion.motor", vm);
        }
        cambios.put("evaluacion.instante", Instant.now().toString());
        return cola.cambiarEstado(q, Set.of(EstadoMensaje.PENDIENTE_EVALUACION), destino, cambios)
                .map(x -> new Resultado("APLICADO", "APLICADO")).orElseGet(() -> fallido("ESTADO_NO_EVALUABLE"));
    }

    private static Resultado fallido(String codigo) {
        return new Resultado("FALLIDO", codigo);
    }

    private void escribirDurable(Path dir, Path destino, byte[] datos) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.deleteIfExists(temporal);
        try (FileChannel c = fs.crear(temporal)) {
            ByteBuffer b = ByteBuffer.wrap(datos);
            while (b.hasRemaining()) {
                c.write(b);
            }
            fs.forzar(c);
        }
        fs.reemplazar(temporal, destino);
        fs.sincronizarDirectorio(dir);
    }
}
