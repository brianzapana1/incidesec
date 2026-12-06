package com.incidesec.smtp.integracion;

import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.IdCola;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Órdenes LIBERAR y RETENER autorizadas en IncideSec (F5). IncideSec decide quién puede liberar (permisos, doble
 * aprobación o liberación directa, auditoría); este servidor solo ejecuta las órdenes que le entrega la API con la clave
 * ORDENES de SU fuente, y comprueba antes el estado real del mensaje en su cola:
 * <ul>
 *   <li>identificador de orden (UUID) y de cola con forma estricta;</li>
 *   <li>el mensaje existe y, si IncideSec indica destinatario, figura entre los del mensaje (otro mensaje: MENSAJE_DISTINTO);</li>
 *   <li>LIBERAR solo sobre RETENIDO; RETENER solo sobre lo que aún no se entregó.</li>
 * </ul>
 * La transición es un comparar-y-cambiar durable ({@link ColaDurable#cambiarEstado}). El resultado se guarda en
 * {@code ordenes/<id>} ANTES de confirmarlo: si la confirmación se pierde, la vuelta siguiente reconfirma sin repetir.
 * Liberar NO es entregar: la entrega (F6) es un hecho posterior y se informa aparte (evento ENTREGA).
 * Códigos de motivo compatibles con el adaptador Python ({@code LIBERADA}, {@code NO_EN_HOLD}, ...).
 */
public final class Ordenes {

    private static final Logger LOG = Logger.getLogger(Ordenes.class.getName());
    static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    public record Resultado(String estado, String codigo) {
        Map<String, Object> comoJson() {
            return Map.of("estado", estado, "codigo", codigo);
        }
    }

    private final ColaDurable cola;
    private final SistemaArchivos fs;
    private final Path dir;

    public Ordenes(ColaDurable cola) throws IOException {
        this.cola = cola;
        this.fs = cola.sistemaArchivos();
        this.dir = cola.directorio().resolve("ordenes");
        if (Files.isSymbolicLink(dir)) {
            throw new IOException("ordenes: enlace simbolico");
        }
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(dir);
        }
        if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    /** @return el resultado a confirmar; vacío si la orden no tiene un id válido (no hay a quién informar) */
    public synchronized Optional<Resultado> tratar(Map<String, Object> o) throws IOException {
        if (!(o.get("id") instanceof String id) || !UUID.matcher(id).matches()) {
            return Optional.empty();
        }
        Path guardado = dir.resolve(id);
        if (Files.isRegularFile(guardado, LinkOption.NOFOLLOW_LINKS)) {
            String[] t = Files.readString(guardado, StandardCharsets.US_ASCII).strip().split(" ");
            if (t.length == 2) {
                return Optional.of(new Resultado(t[0], t[1]));
            }
            throw new IOException("resultado de orden ilegible");
        }
        Resultado r = resolver(id, o);
        escribirDurable(guardado, (r.estado() + " " + r.codigo()).getBytes(StandardCharsets.US_ASCII));
        LOG.info("orden " + id + " " + r.estado() + " " + r.codigo());
        return Optional.of(r);
    }

    private Resultado resolver(String id, Map<String, Object> o) throws IOException {
        String tipo = o.get("tipo") instanceof String s ? s : "";
        String q = o.get("smtpQueueId") instanceof String s ? s : "";
        if (!Set.of("LIBERAR", "RETENER").contains(tipo) || !IdCola.valido(q)) {
            return fallida("ORDEN_INVALIDA");
        }
        Optional<Metadatos> md = cola.leer(q);
        if (md.isEmpty()) {
            return fallida("NO_EN_COLA");
        }
        if (o.get("destinatario") instanceof String dest && !dest.isEmpty()
                && md.get().destinatarios().stream().noneMatch(d -> d.toLowerCase(Locale.ROOT).equals(dest.toLowerCase(Locale.ROOT)))) {
            return fallida("MENSAJE_DISTINTO"); // la orden habla de otro mensaje
        }
        EstadoMensaje e = md.get().estado();
        Map<String, String> a = md.get().atributos();
        if (tipo.equals("LIBERAR")) {
            if (e == EstadoMensaje.LIBERADO && id.equals(a.get("orden.liberar.id"))) {
                return new Resultado("EJECUTADA", "LIBERADA"); // ya aplicada (caída entre el cambio y el registro)
            }
            if (e == EstadoMensaje.ENTREGADO || e == EstadoMensaje.ENTREGA_FALLIDA) {
                return fallida("YA_ENTREGADO");
            }
            if (e == EstadoMensaje.BLOQUEADO) {
                return fallida("NO_LIBERABLE"); // F8: spam, phishing o indicio de malware; ninguna orden lo libera
            }
            // Evaluacion INCIERTA (IA 1 se abstuvo o no estuvo disponible): el backend solo emite esta orden tras la solicitud/aprobacion humana
            // (o la liberacion directa por permiso) y marca evaluacionIncierta=true. Sin la marca, un PENDIENTE_EVALUACION no se libera.
            boolean incierta = e == EstadoMensaje.PENDIENTE_EVALUACION && Boolean.TRUE.equals(o.get("evaluacionIncierta"));
            if (e != EstadoMensaje.RETENIDO && !incierta) {
                return fallida("NO_EN_HOLD");
            }
            return cola.cambiarEstado(q, Set.of(e), EstadoMensaje.LIBERADO,
                    Map.of("orden.liberar.id", id, "orden.liberar.instante", Instant.now().toString()))
                    .map(x -> new Resultado("EJECUTADA", "LIBERADA")).orElseGet(() -> fallida("NO_EN_HOLD"));
        }
        if (e == EstadoMensaje.PENDIENTE_EVALUACION || e == EstadoMensaje.BLOQUEADO) {
            // F8: retener un pendiente lo haría liberable sin veredicto; un bloqueado ya está fuera de la entrega.
            return fallida("NO_APLICABLE");
        }
        if (e == EstadoMensaje.RETENIDO) {
            return id.equals(a.get("orden.retener.id")) ? new Resultado("EJECUTADA", "RETENIDA") : fallida("YA_EN_HOLD");
        }
        if (e == EstadoMensaje.ENTREGADO || e == EstadoMensaje.ENTREGA_FALLIDA) {
            return fallida("YA_ENTREGADO");
        }
        return cola.cambiarEstado(q, Set.of(EstadoMensaje.PENDIENTE_ENTREGA, EstadoMensaje.LIBERADO, EstadoMensaje.ACEPTADO),
                        EstadoMensaje.RETENIDO, Map.of("orden.retener.id", id, "orden.retener.instante", Instant.now().toString()))
                .map(x -> new Resultado("EJECUTADA", "RETENIDA")).orElseGet(() -> fallida("YA_ENTREGADO"));
    }

    private static Resultado fallida(String codigo) {
        return new Resultado("FALLIDA", codigo);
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
        fs.reemplazar(temporal, destino);
        fs.sincronizarDirectorio(dir);
    }
}
