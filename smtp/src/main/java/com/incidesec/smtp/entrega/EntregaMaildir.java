package com.incidesec.smtp.entrega;

import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Entrega local de laboratorio en buzones Maildir (F6, D-SMTP-F6-01). Un buzón es {@code <raíz>/<dirección>/} con
 * {@code tmp/}, {@code new/} y {@code cur/}: el mensaje se escribe en {@code tmp/}, se fuerza al disco y se RENOMBRA a
 * {@code new/}, de modo que un lector nunca ve un archivo a medias (convención Maildir).
 * <p>
 * Solo se entregan mensajes {@code PENDIENTE_ENTREGA} o {@code LIBERADO}; un {@code RETENIDO} nunca. Cada destinatario
 * tiene su propio estado ({@code entrega.<n>.estado}): un mensaje solo pasa a {@code ENTREGADO} cuando TODOS tienen
 * copia. El nombre del archivo es determinista ({@code <id>.<n>.incidesec}): si el proceso cae entre publicar la copia
 * y anotar el estado, la vuelta siguiente la encuentra y no crea un duplicado.
 * <p>
 * La copia entregada = cabeceras de traza ({@code Return-Path}, {@code Received}, F7: {@code Authentication-Results}) +
 * el original sin tocar; el original y su SHA-256 se conservan en la cola como evidencia. Esto NO es IMAP, POP3 ni
 * webmail: es un almacén de archivos que lee {@link VisorBuzon}.
 */
public final class EntregaMaildir {

    private static final Logger LOG = Logger.getLogger(EntregaMaildir.class.getName());
    /** Dirección apta como nombre de directorio: sin '/', sin '..', sin empezar por punto. */
    static final Pattern BUZON = Pattern.compile("[a-z0-9_+-][a-z0-9._+-]{0,63}@[a-z0-9-]+(\\.[a-z0-9-]+)+");
    static final int MAX_INTENTOS = 8;
    static final Duration ESPERA_BASE = Duration.ofSeconds(30);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);
    private static final Pattern HELO_SEGURO = Pattern.compile("[^A-Za-z0-9.:\\[\\]-]");

    /** Cabeceras propias que se añaden a la copia (F7 aporta Authentication-Results). */
    @FunctionalInterface
    public interface CabecerasExtra {
        List<String> para(Metadatos md);
    }

    private final ColaDurable cola;
    private final SistemaArchivos fs;
    private final Path raiz;
    private final String servidor;
    private final CabecerasExtra extra;
    private final Supplier<Instant> reloj;

    /**
     * @param destinatarios buzones permitidos (los de {@code --destinatarios}); se crean al arrancar
     * @throws IllegalArgumentException si una dirección no sirve como nombre de buzón
     */
    public EntregaMaildir(ColaDurable cola, Path raiz, String servidor, Set<String> destinatarios, CabecerasExtra extra,
                          Supplier<Instant> reloj) throws IOException {
        this.cola = cola;
        this.fs = cola.sistemaArchivos();
        this.servidor = servidor;
        this.extra = extra;
        this.reloj = reloj;
        this.raiz = directorio(raiz);
        for (String d : destinatarios) {
            String b = d.toLowerCase(Locale.ROOT);
            if (!BUZON.matcher(b).matches() || b.contains("..")) {
                throw new IllegalArgumentException("destinatario no apto como buzon local: " + d);
            }
            Path buzon = directorio(this.raiz.resolve(b));
            for (String s : List.of("tmp", "new", "cur")) {
                directorio(buzon.resolve(s));
            }
        }
    }

    private static Path directorio(Path d) throws IOException {
        if (Files.isSymbolicLink(d)) {
            throw new IOException("buzones: enlace simbolico en " + d.getFileName()); // no se sigue fuera de la raíz
        }
        if (!Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(d);
        }
        if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("buzones: se esperaba un directorio: " + d.getFileName());
        }
        if (d.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(d, PosixFilePermissions.fromString("rwx------"));
        }
        return d;
    }

    /** Una vuelta: intenta entregar todo lo pendiente cuyo próximo intento ya llegó. */
    public void ejecutar() throws IOException {
        for (String id : cola.identificadores()) {
            Optional<Metadatos> md;
            try {
                md = cola.leer(id);
            } catch (IOException e) {
                continue;
            }
            if (md.isPresent() && (md.get().estado() == EstadoMensaje.PENDIENTE_ENTREGA || md.get().estado() == EstadoMensaje.LIBERADO)
                    && toca(md.get())) {
                try {
                    entregar(md.get());
                } catch (RuntimeException e) { // un mensaje problemático no bloquea la entrega de los demás
                    LOG.warning("entrega: error inesperado con " + id + " (" + e.getClass().getSimpleName() + "); se reintentara");
                }
            }
        }
    }

    private boolean toca(Metadatos md) {
        String s = md.atributos().get("entrega.siguiente");
        try {
            return s == null || !Instant.parse(s).isAfter(reloj.get());
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Entrega a cada destinatario pendiente y anota el resultado en UNA transición de estado. */
    void entregar(Metadatos md) throws IOException {
        Map<String, String> cambios = new LinkedHashMap<>();
        byte[] original = Files.readAllBytes(cola.contenido(md.id()));
        boolean integro = original.length == md.octetos() && sha256(original).equals(md.sha256());
        boolean temporal = false;
        for (int n = 1; n <= md.destinatarios().size(); n++) {
            if (!md.entrega(n).equals("PENDIENTE")) {
                continue; // ya entregado o fallido en una vuelta anterior
            }
            String buzon = md.destinatarios().get(n - 1).toLowerCase(Locale.ROOT);
            Path dir = raiz.resolve(buzon);
            if (!integro || !BUZON.matcher(buzon).matches() || !Files.isDirectory(dir.resolve("new"), LinkOption.NOFOLLOW_LINKS)) {
                cambios.put("entrega." + n + ".estado", "FALLIDO");
                cambios.put("entrega." + n + ".motivo", integro ? "BUZON_INEXISTENTE" : "INTEGRIDAD_FALLIDA");
                continue;
            }
            byte[] copia = copia(md, original, buzon);
            String nombre = md.id() + "." + n + ".incidesec";
            try {
                if (!yaEntregado(dir, nombre)) {
                    publicar(dir, nombre, copia);
                }
                cambios.put("entrega." + n + ".estado", "ENTREGADO");
                cambios.put("entrega." + n + ".sha256", sha256(copia));
            } catch (IOException e) {
                temporal = true; // disco lleno, permisos...: se reintenta con espera
                LOG.warning("entrega: fallo temporal de " + md.id() + " destinatario " + n + " (" + e.getClass().getSimpleName() + ")");
            }
        }
        Metadatos previsto = md.con(md.estado(), cambios);
        boolean pendientes = false;
        boolean fallidos = false;
        for (int n = 1; n <= md.destinatarios().size(); n++) {
            pendientes |= previsto.entrega(n).equals("PENDIENTE");
            fallidos |= previsto.entrega(n).equals("FALLIDO");
        }
        EstadoMensaje nuevo = md.estado();
        if (pendientes && temporal) {
            int intentos = Integer.parseInt(md.atributos().getOrDefault("entrega.intentos", "0")) + 1;
            cambios.put("entrega.intentos", Integer.toString(intentos));
            if (intentos >= MAX_INTENTOS) {
                for (int n = 1; n <= md.destinatarios().size(); n++) {
                    if (previsto.entrega(n).equals("PENDIENTE")) {
                        cambios.put("entrega." + n + ".estado", "FALLIDO");
                        cambios.put("entrega." + n + ".motivo", "REINTENTOS_AGOTADOS");
                    }
                }
                pendientes = false;
                fallidos = true;
            } else {
                cambios.put("entrega.siguiente", reloj.get().plus(ESPERA_BASE.multipliedBy(1L << Math.min(intentos, 10))).toString());
            }
        }
        if (!pendientes) {
            nuevo = fallidos ? EstadoMensaje.ENTREGA_FALLIDA : EstadoMensaje.ENTREGADO;
            cambios.put("entrega.instante", reloj.get().toString());
            cambios.put("entrega.siguiente", "");
        }
        if (cambios.isEmpty()) {
            return;
        }
        cola.cambiarEstado(md.id(), Set.of(md.estado()), nuevo, cambios);
        LOG.info("entrega: " + md.id() + " " + nuevo);
    }

    /** Cabeceras de traza + original. Valores saneados: ninguno puede contener CR o LF (inyección de cabeceras). */
    byte[] copia(Metadatos md, byte[] original, String buzon) {
        StringBuilder c = new StringBuilder();
        // RFC 5321 §4.4: la entrega final añade Return-Path con la ruta inversa de MAIL FROM.
        c.append("Return-Path: <").append(md.remitente()).append(">\r\n");
        // RFC 5321 §4.4: traza de recepción. Se fecha con el instante de la aceptación, no con el de la entrega.
        c.append("Received: from ").append(HELO_SEGURO.matcher(md.helo()).replaceAll("_")).append(" ([").append(md.ipCliente())
                .append("])\r\n\tby ").append(servidor).append(" (IncideSec-SMTP) with ").append(md.atributos().containsKey("autenticacion.tls") ? "ESMTPS" : "ESMTP").append(" id ").append(md.id())
                .append("\r\n\tfor <").append(buzon).append(">; ").append(FECHA.format(md.recibido())).append("\r\n");
        for (String h : extra.para(md)) {
            if (h.indexOf('\r') >= 0 || h.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("cabecera con salto de linea"); // error de programación, nunca dato
            }
            c.append(h).append("\r\n");
        }
        if ("ADVERTIR".equals(md.atributos().get("decision.accion"))) {
            c.append("X-IncideSec-Advertencia: politica=").append(md.atributos().getOrDefault("decision.regla", "")).append("\r\n");
        }
        c.append("X-IncideSec-Cola: ").append(md.id()).append("; sha256-original=").append(md.sha256()).append("\r\n");
        ByteArrayOutputStream r = new ByteArrayOutputStream(original.length + c.length());
        r.writeBytes(c.toString().getBytes(StandardCharsets.US_ASCII));
        r.writeBytes(neutralizar(original, servidor));
        return r.toByteArray();
    }

    /**
     * RFC 8601 §5: un Authentication-Results que YA venía en el mensaje y dice ser de este servidor (mismo authserv-id)
     * es falso; en la copia se renombra a {@code X-IncideSec-AR-Externo} para que ningún lector lo tome por propio.
     * Solo se tocan las cabeceras de la copia; el original de la cola queda intacto.
     */
    static byte[] neutralizar(byte[] original, String servidor) {
        String m = new String(original, StandardCharsets.ISO_8859_1);
        int fin = m.indexOf("\r\n\r\n");
        String cab = fin < 0 ? m : m.substring(0, fin + 2);
        Pattern p = Pattern.compile("(?im)^Authentication-Results:(?=[ \\t]*" + Pattern.quote(servidor) + "(?:[ \\t;(]|$))"); // H-02: $ multilínea casa antes de CR LF
        String nueva = p.matcher(cab).replaceAll("X-IncideSec-AR-Externo:");
        return nueva.equals(cab) ? original : (nueva + m.substring(cab.length())).getBytes(StandardCharsets.ISO_8859_1);
    }

    private static boolean yaEntregado(Path buzon, String nombre) throws IOException {
        if (Files.exists(buzon.resolve("new").resolve(nombre), LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        // Un lector que ya lo vio lo mueve a cur/ con sufijo de banderas (":2,S"): se busca por prefijo.
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(buzon.resolve("cur"), nombre + "*")) {
            return ds.iterator().hasNext();
        }
    }

    private void publicar(Path buzon, String nombre, byte[] copia) throws IOException {
        Path tmp = buzon.resolve("tmp").resolve(nombre);
        Files.deleteIfExists(tmp); // resto de un intento interrumpido: nunca fue visible en new/
        try (FileChannel c = fs.crear(tmp)) {
            ByteBuffer b = ByteBuffer.wrap(copia);
            while (b.hasRemaining()) {
                c.write(b);
            }
            fs.forzar(c);
        }
        fs.mover(tmp, buzon.resolve("new").resolve(nombre));
        fs.sincronizarDirectorio(buzon.resolve("new"));
    }

    static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
