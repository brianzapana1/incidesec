package com.incidesec.smtp.integracion;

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
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Outbox durable de eventos hacia IncideSec (F5, D-SMTP-F5-01).
 * <p>
 * <b>El estado aceptado ES el outbox:</b> cada {@code estado/<id>.properties} genera, de forma determinista, sus eventos
 * FILTRADO (uno por destinatario) y, tras la entrega de F6, sus eventos ENTREGA. Solo se guarda aparte el hecho de que
 * IncideSec ya los recibió: un marcador vacío en {@code outbox/enviados/}. Así no existe ninguna ventana entre «aceptar» y
 * «encolar el evento»: un mensaje aceptado siempre tiene su evento pendiente hasta que se confirma, también tras
 * {@code kill -9}. Al reiniciar se reconstruye por comparación (reconciliación), sin estado en memoria.
 * <p>
 * Los mensajes NO aceptados (RECHAZAR, DIFERIR) no tienen estado: su evento se escribe en {@code outbox/rechazos/} en el
 * momento del rechazo (mejor esfuerzo; si falla, la respuesta SMTP no cambia).
 * <p>
 * Entrega <b>al menos una vez</b>: si se pierde la confirmación, el evento se reenvía con la misma identidad
 * (cola, destinatario, fase, segundo) y el backend lo cuenta como DUPLICADA. No se promete «exactamente una vez».
 */
public final class Outbox implements ColaDurable.ObservadorRechazos {

    private static final Logger LOG = Logger.getLogger(Outbox.class.getName());
    static final String DIR = "outbox";
    static final int MAX_RECHAZOS = 10_000;
    static final int MAX_ADJUNTOS = 20; // tope del contrato EventoCorreo

    /** Una unidad de envío: los eventos de un hecho (un mensaje en una fase, o un rechazo) y su marcador. */
    public record Pendiente(String marcador, List<Map<String, Object>> eventos, Path rechazo) {
    }

    private final ColaDurable cola;
    private final SistemaArchivos fs;
    private final String version;
    private final Path enviados;
    private final Path rechazos;
    private final Path descartados;

    public Outbox(ColaDurable cola, String version) throws IOException {
        this.cola = cola;
        this.fs = cola.sistemaArchivos();
        this.version = version;
        Path raiz = crear(cola.directorio().resolve(DIR));
        this.enviados = crear(raiz.resolve("enviados"));
        this.rechazos = crear(raiz.resolve("rechazos"));
        this.descartados = crear(raiz.resolve("descartados"));
    }

    private static Path crear(Path d) throws IOException {
        if (Files.isSymbolicLink(d)) {
            throw new IOException("outbox: enlace simbolico en " + d.getFileName());
        }
        if (!Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(d);
        }
        if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("outbox: se esperaba un directorio: " + d.getFileName());
        }
        if (d.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(d, PosixFilePermissions.fromString("rwx------"));
        }
        return d;
    }

    // ------------------------------------------------------------------ rechazos

    @Override
    public void rechazado(Sobre sobre, String sesion, String ipCliente, String respuesta, Map<String, String> atributos) {
        try {
            if (contar(rechazos) >= MAX_RECHAZOS) {
                LOG.warning("outbox: tope de eventos de rechazo pendientes; este rechazo no se informara");
                return;
            }
            String rid = new IdCola().nuevo();
            EstadoMensaje e = respuesta.startsWith("5") ? EstadoMensaje.RECHAZADO : EstadoMensaje.DIFERIDO;
            Map<String, String> a = new LinkedHashMap<>(atributos);
            a.put("decision.respuesta", respuesta.substring(0, 3));
            Metadatos md = new Metadatos(rid, e, Instant.now(), sobre.helo(), sobre.remitente(), sobre.destinatarios(), 0,
                    "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sesion, ipCliente, a);
            escribirDurable(rechazos.resolve(rid + ".properties"), md.serializar());
        } catch (IOException | RuntimeException ex) {
            LOG.warning("outbox: no se pudo guardar el evento de rechazo (" + ex.getClass().getSimpleName() + ")");
        }
    }

    // ------------------------------------------------------------------ pendientes

    /** Hasta {@code max} eventos pendientes, agrupados por unidad. Nunca parte una unidad. */
    public List<Pendiente> pendientes(int max) throws IOException {
        List<Pendiente> r = new ArrayList<>();
        int total = 0;
        for (String id : cola.identificadores()) {
            Optional<Metadatos> md;
            try {
                md = cola.leer(id);
            } catch (IOException e) {
                continue; // corrupto: lo aparta la recuperación al arrancar; no bloquea el resto
            }
            if (md.isEmpty()) {
                continue;
            }
            Pendiente p = null;
            if (!marcado(id + ".F")) {
                p = new Pendiente(id + ".F", filtrado(md.get()), null);
            } else if ((md.get().estado() == EstadoMensaje.ENTREGADO || md.get().estado() == EstadoMensaje.ENTREGA_FALLIDA)
                    && !marcado(id + ".E")) {
                p = new Pendiente(id + ".E", entrega(md.get()), null); // ENTREGA exige FILTRADO previo en el backend
            }
            if (p != null && !p.eventos().isEmpty()) {
                if (total + p.eventos().size() > max) {
                    return r;
                }
                r.add(p);
                total += p.eventos().size();
            }
        }
        for (Path f : listar(rechazos)) {
            String n = f.getFileName().toString();
            if (!n.endsWith(".properties") || !Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > Metadatos.MAX_OCTETOS_ARCHIVO) {
                continue;
            }
            String rid = n.substring(0, n.length() - ".properties".length());
            Metadatos md;
            try {
                md = Metadatos.leer(Files.readAllBytes(f), rid, Long.MAX_VALUE);
            } catch (IOException e) {
                continue;
            }
            List<Map<String, Object>> ev = rechazo(md);
            if (total + ev.size() > max) {
                return r;
            }
            r.add(new Pendiente("R" + rid, ev, f));
            total += ev.size();
        }
        return r;
    }

    private List<Map<String, Object>> filtrado(Metadatos md) {
        String accion = switch (md.estado()) {
            case ACEPTADO -> "DESCONOCIDA"; // F2 sin política: no se inventa una acción
            default -> md.atributos().getOrDefault("decision.accion", "DESCONOCIDA");
        };
        String relay = accion.equals("ENTREGAR") || accion.equals("ADVERTIR") ? "PENDIENTE" : "NO_APLICA";
        List<Map<String, Object>> r = new ArrayList<>();
        for (String d : md.destinatarios()) {
            Map<String, Object> e = base(md, d, "FILTRADO", md.recibido());
            e.put("smtpQueueId", md.id());
            e.put("accionSmtp", accion);
            e.put("codigoRespuestaSmtp", 250);
            e.put("estadoRelay", relay);
            r.add(e);
        }
        return r;
    }

    private List<Map<String, Object>> entrega(Metadatos md) {
        Instant cuando = instante(md.atributos().get("entrega.instante"), md.recibido());
        List<Map<String, Object>> r = new ArrayList<>();
        for (int i = 0; i < md.destinatarios().size(); i++) {
            String estado = md.entrega(i + 1);
            if (estado.equals("PENDIENTE")) {
                continue;
            }
            Map<String, Object> e = base(md, md.destinatarios().get(i), "ENTREGA", cuando);
            e.put("smtpQueueId", md.id());
            // La entrega es la acción efectiva (también tras una liberación): ENTREGADO exige ENTREGAR o ADVERTIR.
            e.put("accionSmtp", "ADVERTIR".equals(md.atributos().get("decision.accion")) ? "ADVERTIR" : "ENTREGAR");
            e.put("estadoRelay", estado.equals("ENTREGADO") ? "ENTREGADO" : "FALLIDO");
            r.add(e);
        }
        return r;
    }

    private List<Map<String, Object>> rechazo(Metadatos md) {
        boolean rechazado = md.estado() == EstadoMensaje.RECHAZADO;
        List<Map<String, Object>> r = new ArrayList<>();
        for (String d : md.destinatarios()) {
            Map<String, Object> e = base(md, d, "FILTRADO", md.recibido());
            e.put("smtpSesionId", md.sesion() + "-" + md.id()); // sin cola: no se aceptó; id único del rechazo
            e.put("accionSmtp", rechazado ? "RECHAZAR" : "DIFERIR");
            e.put("codigoRespuestaSmtp", Integer.parseInt(md.atributos().getOrDefault("decision.respuesta", rechazado ? "550" : "451")));
            e.put("estadoRelay", "NO_APLICA");
            r.add(e);
        }
        return r;
    }

    /** Campos comunes. Procedencia: motor propio en motivoTecnico; los campos de Rspamd NUNCA se rellenan (H-INT-18). */
    private Map<String, Object> base(Metadatos md, String destinatario, String fase, Instant cuando) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("remitente", md.remitente().isEmpty() ? "<>" : md.remitente());
        e.put("destinatario", destinatario);
        e.put("fase", fase);
        e.put("fechaEvento", cuando.truncatedTo(ChronoUnit.SECONDS).toString()); // estable: forma parte de la identidad
        for (String auth : List.of("spf", "dkim", "dmarc")) { // F7: solo si se evaluaron de verdad
            String v = md.atributos().get("autenticacion." + auth);
            if (v != null && v.matches("PASS|FAIL|SOFTFAIL|NEUTRAL|NONE|TEMPERROR|PERMERROR")) {
                e.put("resultado" + Character.toUpperCase(auth.charAt(0)) + auth.substring(1), v);
            }
        }
        String asunto = md.atributos().get("analisis.asunto"), messageId = md.atributos().get("analisis.messageId");
        if (asunto != null && !asunto.isBlank()) {
            e.put("asunto", asunto);
        }
        if (messageId != null && !messageId.isBlank()) {
            e.put("messageId", messageId);
        }
        e.put("motivoTecnico", motivo(md));
        e.put("referenciaLog", "incidesec-smtp:" + md.id());
        List<Map<String, Object>> adj = adjuntos(md);
        if (!adj.isEmpty()) {
            e.put("adjuntos", adj);
        }
        return e;
    }

    String motivo(Metadatos md) {
        Map<String, String> a = md.atributos();
        StringBuilder s = new StringBuilder("motor=incidesec-smtp/").append(version).append("; procedencia=analisis propio ISC (no Rspamd)");
        appendSi(s, "politica.origen", a.get("decision.politica.origen"));
        appendSi(s, "politica.version", a.get("decision.politica.version"));
        String h = a.get("decision.politica.sha256");
        appendSi(s, "politica.sha256", h == null ? null : h.substring(0, Math.min(16, h.length())));
        appendSi(s, "regla", a.get("decision.regla"));
        appendSi(s, "puntuacionIsc", a.get("analisis.puntuacion"));
        appendSi(s, "indicadores", a.get("analisis.indicadores"));
        appendSi(s, "orden", a.get("orden.liberar.id"));
        return s.length() > 2000 ? s.substring(0, 2000) : s.toString();
    }

    private static void appendSi(StringBuilder s, String clave, String valor) {
        if (valor != null && !valor.isEmpty()) {
            s.append("; ").append(clave).append('=').append(valor);
        }
    }

    private static List<Map<String, Object>> adjuntos(Metadatos md) {
        String huellas = md.atributos().getOrDefault("analisis.adjuntosSha256", "");
        if (huellas.isEmpty()) {
            return List.of();
        }
        String[] h = huellas.split(",");
        String[] n = md.atributos().getOrDefault("analisis.adjuntosNombres", "").split(",", -1);
        List<Map<String, Object>> r = new ArrayList<>();
        for (int i = 0; i < h.length && i < MAX_ADJUNTOS; i++) {
            Map<String, Object> a = new LinkedHashMap<>();
            if (i < n.length && !n[i].isEmpty()) {
                a.put("nombreOriginal", n[i]);
            }
            a.put("sha256", h[i]);
            r.add(a);
        }
        return r;
    }

    private static Instant instante(String v, Instant defecto) {
        try {
            return v == null ? defecto : Instant.parse(v);
        } catch (RuntimeException e) {
            return defecto;
        }
    }

    // ------------------------------------------------------------------ confirmación

    /** IncideSec registró (o ya tenía) todos los eventos de la unidad: se marca y no se vuelve a enviar. */
    public void confirmar(Pendiente p) throws IOException {
        if (p.rechazo() != null) {
            fs.mover(p.rechazo(), enviados.resolve(p.marcador() + ".properties"));
        } else {
            escribirDurable(enviados.resolve(p.marcador()), new byte[0]);
        }
        fs.sincronizarDirectorio(enviados);
    }

    /** IncideSec rechazó la unidad por un motivo que no cambiará al reintentar: se aparta con el motivo (sin datos). */
    public void descartar(Pendiente p, String motivo) throws IOException {
        String m = motivo.replaceAll("[^A-Za-z0-9_.:-]", "_");
        escribirDurable(descartados.resolve(p.marcador()), (m.length() > 120 ? m.substring(0, 120) : m).getBytes(StandardCharsets.US_ASCII));
        if (p.rechazo() != null) {
            Files.deleteIfExists(p.rechazo());
        } else {
            escribirDurable(enviados.resolve(p.marcador()), new byte[0]); // no se reintenta
        }
        LOG.warning("outbox: unidad " + p.marcador() + " descartada por IncideSec: " + m);
    }

    private boolean marcado(String marcador) {
        return Files.exists(enviados.resolve(marcador), LinkOption.NOFOLLOW_LINKS);
    }

    private void escribirDurable(Path destino, byte[] datos) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.deleteIfExists(temporal);
        try (FileChannel c = fs.crear(temporal)) {
            ByteBuffer b = ByteBuffer.wrap(datos);
            while (b.hasRemaining()) {
                c.write(b);
            }
            fs.forzar(c);
        }
        try {
            fs.mover(temporal, destino);
        } catch (FileAlreadyExistsException e) {
            Files.deleteIfExists(temporal); // ya estaba: misma unidad confirmada dos veces
        }
        fs.sincronizarDirectorio(destino.getParent());
    }

    private static List<Path> listar(Path d) throws IOException {
        List<Path> r = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            ds.forEach(r::add);
        }
        r.sort(null);
        return r;
    }

    private static int contar(Path d) throws IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            int n = 0;
            for (Path ignorado : ds) {
                n++;
            }
            return n;
        }
    }
}
